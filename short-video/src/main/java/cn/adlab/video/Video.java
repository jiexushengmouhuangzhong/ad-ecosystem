package cn.adlab.video;

record Video(String id, String title, String description, String creator, String topicId,
             String assetUrl, String posterUrl, int position, boolean published) {}
